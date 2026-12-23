package com.groupbrief.app.data.local

import com.groupbrief.app.domain.model.MessageCategory
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.domain.report.DailyReport
import com.groupbrief.app.domain.report.ReportMessage
import com.groupbrief.app.domain.report.ReportQa
import com.groupbrief.app.domain.report.ReportTodo
import org.json.JSONArray
import org.json.JSONObject

/**
 * 日报 payloadJson 的编解码，只用 Android 自带的 org.json，不引入序列化库。
 *
 * JSON 结构与原版 0.1.7 保持一致（date/totalMessages/noiseCount/important/todos/
 * noteworthy/qas，键名与枚举都用 name()），另外多写一个 uncertainTimeCount：
 * 老版本的行没有这个键，解析时按 0 处理；老版本解析新行时会忽略这个多余的键。
 */
object ReportPayloadCodec {

    fun encode(report: DailyReport): String = JSONObject().apply {
        put("date", report.date)
        put("totalMessages", report.totalMessages)
        put("noiseCount", report.noiseCount)
        put("uncertainTimeCount", report.uncertainTimeCount)
        // 兼容合并视图：通知 = 重要 + 值得一看（已合并）
        put("notifications", report.notifications.messagesToJsonArray())
        // 旧字段继续写出，保证回退旧版本时仍能读到内容
        put("important", report.important.messagesToJsonArray())
        put("todos", report.todos.todosToJsonArray())
        put("noteworthy", report.noteworthy.messagesToJsonArray())
        put("qas", report.qas.qasToJsonArray())
    }.toString()

    /** 解析失败（脏数据、缺少 date）时返回 null，交给调用方按“没有结构化日报”处理。 */
    fun decode(raw: String?): DailyReport? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            val important = json.optJSONArray("important").orEmpty().mapObjects { messageFromJson(it) }
            val noteworthy = json.optJSONArray("noteworthy").orEmpty().mapObjects { messageFromJson(it) }
            // 老数据没有 notifications 键，用 important + noteworthy 兜底
            val notifications = json.optJSONArray("notifications")?.let { array ->
                array.mapObjects { messageFromJson(it) }
            } ?: (important + noteworthy)

            DailyReport(
                date = json.getString("date"),
                totalMessages = json.optInt("totalMessages"),
                noiseCount = json.optInt("noiseCount"),
                important = important,
                todos = json.optJSONArray("todos").orEmpty().mapObjects { todoFromJson(it) },
                qas = json.optJSONArray("qas").orEmpty().mapObjects { qaFromJson(it) },
                noteworthy = noteworthy,
                uncertainTimeCount = json.optInt("uncertainTimeCount"),
                notifications = notifications,
            )
        }.getOrNull()
    }

    // 注意：泛型扩展函数在 JVM 上会擦除成同一个签名（List -> JSONArray），
    // 三个同名扩展会触发 "Platform declaration clash"，因此分别命名。
    private fun List<ReportMessage>.messagesToJsonArray(): JSONArray = JSONArray().also { array ->
        forEach { array.put(it.toJson()) }
    }

    private fun List<ReportTodo>.todosToJsonArray(): JSONArray = JSONArray().also { array ->
        forEach { array.put(it.toJson()) }
    }

    private fun List<ReportQa>.qasToJsonArray(): JSONArray = JSONArray().also { array ->
        forEach { array.put(it.toJson()) }
    }

    private fun ReportMessage.toJson(): JSONObject = JSONObject().apply {
        put("platform", platform.name)
        put("groupId", groupId ?: JSONObject.NULL)
        put("sourceMessageIds", JSONArray(sourceMessageIds))
        put("groupName", groupName)
        put("sender", sender)
        put("content", content)
        put("category", category.name)
        put("occurredAt", occurredAt)
        put("occurredAtKnown", occurredAtKnown)
        put("deadlineText", deadlineText ?: JSONObject.NULL)
        put("deadlineIso", deadlineIso ?: JSONObject.NULL)
        put("attachmentPaths", JSONArray(attachmentPaths))
        put("manualOpenHint", manualOpenHint ?: JSONObject.NULL)
        put("mergedCount", mergedCount)
    }

    private fun ReportTodo.toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("groupId", groupId ?: JSONObject.NULL)
        put("sourceMessageIds", JSONArray(sourceMessageIds))
        put("deadlineText", deadlineText)
        put("deadlineIso", deadlineIso ?: JSONObject.NULL)
        // 0.1.7 的键名是 sourceGroup，保持一致以便新旧数据互通
        put("sourceGroup", groupName)
    }

    private fun ReportQa.toJson(): JSONObject = JSONObject().apply {
        put("question", question)
        put("groupId", groupId ?: JSONObject.NULL)
        put("sourceMessageIds", JSONArray(sourceMessageIds))
        put("asker", asker)
        put("groupName", groupName)
        put("answer", answer ?: JSONObject.NULL)
        put("answerSender", answerSender ?: JSONObject.NULL)
    }

    private fun messageFromJson(json: JSONObject): ReportMessage = ReportMessage(
        platform = PlatformType.fromStorage(json.optString("platform")),
        groupId = json.optStringOrNull("groupId"),
        sourceMessageIds = json.optJSONArray("sourceMessageIds").stringList(),
        groupName = json.optString("groupName"),
        sender = json.optString("sender"),
        content = json.optString("content"),
        category = json.optEnum("category", MessageCategory.NOISE),
        occurredAt = json.optLong("occurredAt"),
        occurredAtKnown = json.optBoolean("occurredAtKnown", true),
        deadlineText = json.optStringOrNull("deadlineText"),
        deadlineIso = json.optStringOrNull("deadlineIso"),
        attachmentPaths = json.optJSONArray("attachmentPaths").stringList(),
        manualOpenHint = json.optStringOrNull("manualOpenHint"),
        mergedCount = json.optInt("mergedCount", 1).coerceAtLeast(1),
    )

    private fun todoFromJson(json: JSONObject): ReportTodo = ReportTodo(
        title = json.optString("title"),
        groupId = json.optStringOrNull("groupId"),
        sourceMessageIds = json.optJSONArray("sourceMessageIds").stringList(),
        deadlineText = json.optString("deadlineText"),
        deadlineIso = json.optStringOrNull("deadlineIso"),
        groupName = json.optStringOrNull("sourceGroup") ?: "",
    )

    private fun qaFromJson(json: JSONObject): ReportQa = ReportQa(
        question = json.optString("question"),
        groupId = json.optStringOrNull("groupId"),
        sourceMessageIds = json.optJSONArray("sourceMessageIds").stringList(),
        asker = json.optString("asker"),
        groupName = json.optString("groupName"),
        answer = json.optStringOrNull("answer"),
        answerSender = json.optStringOrNull("answerSender"),
    )

    private fun JSONArray?.orEmpty(): JSONArray = this ?: JSONArray()

    private fun JSONArray?.stringList(): List<String> {
        val array = this ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private inline fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> {
        val output = ArrayList<T>(length())
        for (index in 0 until length()) {
            optJSONObject(index)?.let { output += transform(it) }
        }
        return output
    }

    private inline fun <reified T : Enum<T>> JSONObject.optEnum(key: String, fallback: T): T =
        runCatching { enumValueOf<T>(optString(key)) }.getOrDefault(fallback)

    /** 老数据里 null 会写成字符串 "null"，空串也按没有处理。 */
    private fun JSONObject.optStringOrNull(key: String): String? =
        optString(key).takeIf { it.isNotBlank() && it != "null" }
}
