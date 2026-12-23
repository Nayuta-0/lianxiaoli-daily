package com.groupbrief.app.domain.sync

import com.groupbrief.app.data.settings.CollectWindow

data class BridgeGroupSyncResult(
    val groupId: String,
    val groupName: String,
    val fetched: Int,
    val inserted: Int,
    val error: String? = null,
)

data class BridgeSyncResult(
    val groups: List<BridgeGroupSyncResult> = emptyList(),
    val insertedCount: Int = 0,
    val loginRequired: Boolean = false,
    val cancelled: Boolean = false,
    val error: String? = null,
) {
    val isSuccess: Boolean get() = error == null && !loginRequired
}

object BridgeSyncWindow {
    fun startAt(window: CollectWindow, now: Long): Long = window.stopBeforeMillis(now) ?: 0L
}
