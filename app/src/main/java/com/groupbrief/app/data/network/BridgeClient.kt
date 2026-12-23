package com.groupbrief.app.data.network

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class BridgeHttpException(
    val code: String,
    val statusCode: Int,
    override val message: String,
) : Exception(message)

interface BridgeGateway {
    suspend fun status(): BridgeStatusDto
    suspend fun groups(): List<BridgeGroupDto>
    suspend fun sync(request: BridgeSyncRequestDto): BridgeSyncResponseDto
    suspend fun messages(groupId: String, startAt: Long, endAt: Long): List<BridgeMessageDto>
    suspend fun summaries(date: String): List<BridgeSummaryDto>
    suspend fun downloadAttachment(id: String, destination: File): Long
}

class HttpBridgeClient(private val config: BridgeConfig) : BridgeGateway {
    override suspend fun status(): BridgeStatusDto = requestJson("/api/v1/status").let { root ->
        val napcat = root.optJSONObject("napcat")
        val qq = root.optJSONObject("qq")
        BridgeStatusDto(
            napcatConnected = napcat?.optBoolean("connected") == true,
            qqLoggedIn = qq?.optBoolean("loggedIn") == true,
            selfId = qq?.optString("selfId")?.takeIf { it.isNotBlank() && it != "null" },
            nickname = qq?.optString("nickname")?.takeIf { it.isNotBlank() && it != "null" },
            reason = qq?.optString("reason")?.takeIf { it.isNotBlank() && it != "null" },
            error = qq?.optString("error")?.takeIf { it.isNotBlank() && it != "null" },
        )
    }

    override suspend fun groups(): List<BridgeGroupDto> = requestJson("/api/v1/groups").optJSONArray("groups").orEmpty().map { item ->
        BridgeGroupDto(
            groupId = item.optString("group_id"),
            groupName = item.optString("group_name"),
            memberCount = item.optInt("member_count"),
        )
    }

    override suspend fun sync(request: BridgeSyncRequestDto): BridgeSyncResponseDto {
        val body = JSONObject()
            .put("group_ids", JSONArray(request.groupIds))
            .put("start_at", request.startAt)
            .put("end_at", request.endAt)
        val root = requestJson("/api/v1/sync", method = "POST", body = body.toString())
        val groups = root.optJSONArray("groups").orEmpty().map { item ->
            BridgeSyncGroupDto(
                groupId = item.optString("group_id"),
                fetched = item.optInt("fetched"),
                inserted = item.optInt("inserted"),
                stopReason = item.optString("stop_reason"),
                error = item.optString("error").takeIf { it.isNotBlank() && it != "null" },
            )
        }
        val counts = root.optJSONObject("counts")
        return BridgeSyncResponseDto(groups, counts?.optInt("fetched") ?: 0, counts?.optInt("inserted") ?: 0)
    }

    override suspend fun messages(groupId: String, startAt: Long, endAt: Long): List<BridgeMessageDto> {
        val root = requestJson("/api/v1/messages?group_id=${encode(groupId)}&start_at=$startAt&end_at=$endAt&limit=2000")
        return root.optJSONArray("messages").orEmpty().map { item ->
            BridgeMessageDto(
                groupId = item.optString("groupId"),
                groupName = item.optString("groupName"),
                messageId = item.optString("messageId"),
                sentAt = item.optLong("sentAt"),
                senderId = item.optString("senderId"),
                senderName = item.optString("senderName"),
                text = item.optString("text"),
                manualOpenHint = item.optString("manualOpenHint").takeIf { it.isNotBlank() && it != "null" },
                attachments = item.optJSONArray("attachments").orEmpty().map { segment ->
                    BridgeAttachmentDto(
                        id = segment.optString("id"),
                        kind = segment.optString("kind"),
                        status = segment.optString("status"),
                        mime = segment.optString("mime").takeIf { it.isNotBlank() && it != "null" },
                        size = segment.optLong("size"),
                        error = segment.optString("error").takeIf { it.isNotBlank() && it != "null" },
                    )
                },
            )
        }
    }

    override suspend fun summaries(date: String): List<BridgeSummaryDto> {
        val root = requestJson("/api/v1/summaries?date=${encode(date)}")
        return root.optJSONArray("summaries").orEmpty().map { summary ->
            val payload = summary.optJSONObject("payload")
            val items = payload?.optJSONArray("items").orEmpty().map { item ->
                BridgeSummaryItemDto(
                    category = item.optString("category"),
                    title = item.optString("title"),
                    detail = item.optString("detail"),
                    deadline = item.optString("deadline").takeIf { it.isNotBlank() && it != "null" },
                    groupId = item.optString("groupId").takeIf { it.isNotBlank() && it != "null" },
                    groupName = item.optString("groupName"),
                    sourceMessageIds = item.optJSONArray("sourceMessageIds").orEmpty().map { it.toString() },
                    incompleteFields = item.optJSONArray("incompleteFields").orEmpty().map { it.toString() },
                )
            }
            BridgeSummaryDto(
                reportDate = summary.optString("reportDate"),
                summaryKey = summary.optString("id"),
                items = items,
                incompleteFields = payload?.optJSONArray("incompleteFields").orEmpty().map { it.toString() },
            )
        }
    }

    override suspend fun downloadAttachment(id: String, destination: File): Long = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        val connection = openConnection("/api/v1/attachments/${encode(id)}", "GET")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw toException(connection, code)
            connection.inputStream.use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            destination.length()
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun requestJson(path: String, method: String = "GET", body: String? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val connection = openConnection(path, method)
            try {
                if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code !in 200..299) throw toException(connection, code)
                val bytes = connection.inputStream.use { stream ->
                    stream.readLimited(code)
                }
                JSONObject(bytes.toString(Charsets.UTF_8))
            } finally {
                connection.disconnect()
            }
        }

    private fun openConnection(path: String, method: String): HttpURLConnection =
        (URL(config.baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 15000
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer ${config.token}")
            setRequestProperty("Accept", "application/json")
            if (method != "GET") setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }

    private fun toException(connection: HttpURLConnection, code: Int): BridgeHttpException {
        val message = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val json = runCatching { JSONObject(message) }.getOrNull()
        val error = json?.optJSONObject("error")
        return BridgeHttpException(
            code = error?.optString("code")?.takeIf { it.isNotBlank() } ?: "BRIDGE_ERROR",
            statusCode = code,
            message = error?.optString("message")?.takeIf { it.isNotBlank() } ?: "Bridge 请求失败 ($code)",
        )
    }

    private fun InputStream.readLimited(statusCode: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_JSON_BYTES) throw BridgeHttpException("RESPONSE_TOO_LARGE", statusCode, "Bridge 返回数据过大")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")
    private fun JSONArray?.orEmpty(): List<JSONObject> = this?.let { array ->
        buildList { for (index in 0 until array.length()) array.optJSONObject(index)?.let(::add) }
    } ?: emptyList()

    companion object {
        private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    }
}
