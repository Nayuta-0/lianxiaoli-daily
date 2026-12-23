package com.groupbrief.app.domain.summary

import org.json.JSONArray
import org.json.JSONObject

object WorkBuddySummaryCodec {
    fun encode(summary: WorkBuddySummary): String = JSONObject().apply {
        put("reportDate", summary.reportDate)
        put("incompleteFields", JSONArray(summary.incompleteFields))
        put("items", JSONArray().apply {
            summary.items.forEach { item ->
                put(JSONObject().apply {
                    put("category", item.category)
                    put("title", item.title)
                    put("detail", item.detail)
                    put("deadline", item.deadline ?: JSONObject.NULL)
                    put("groupId", item.groupId ?: JSONObject.NULL)
                    put("groupName", item.groupName)
                    put("sourceMessageIds", JSONArray(item.sourceMessageIds))
                    put("incompleteFields", JSONArray(item.incompleteFields))
                })
            }
        })
    }.toString()

    fun decode(raw: String): WorkBuddySummary? = runCatching {
        val root = JSONObject(raw)
        val items = root.optJSONArray("items")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        WorkBuddySummaryItem(
                            category = item.optString("category"),
                            title = item.optString("title"),
                            detail = item.optString("detail"),
                            deadline = item.optString("deadline").takeIf { it.isNotBlank() && it != "null" },
                            groupId = item.optString("groupId").takeIf { it.isNotBlank() && it != "null" },
                            groupName = item.optString("groupName"),
                            sourceMessageIds = item.optJSONArray("sourceMessageIds").strings(),
                            incompleteFields = item.optJSONArray("incompleteFields").strings(),
                        ),
                    )
                }
            }
        }.orEmpty()
        WorkBuddySummary(
            reportDate = root.optString("reportDate"),
            items = items,
            incompleteFields = root.optJSONArray("incompleteFields").strings(),
        )
    }.getOrNull()

    private fun JSONArray?.strings(): List<String> {
        val array = this ?: return emptyList()
        return buildList { for (index in 0 until array.length()) add(array.optString(index)) }
    }
}
