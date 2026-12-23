package com.groupbrief.app.data.settings

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

/**
 * 采集窗口：决定每次采集往回翻到哪一刻为止。
 */
enum class CollectWindow(val label: String) {
    TODAY("今天 0 点起"),
    LAST_24H("最近 24 小时"),
    LAST_3D("最近 3 天"),
    ALL("不限制（翻到底）"),
    ;

    /** 返回 null 表示不设时间下限（一直翻到底）。 */
    fun stopBeforeMillis(now: Long = System.currentTimeMillis()): Long? = when (this) {
        TODAY -> startOfToday(now)
        LAST_24H -> now - MILLIS_PER_DAY
        LAST_3D -> now - 3 * MILLIS_PER_DAY
        ALL -> null
    }

    /** 本地时区当天 00:00:00.000。 */
    private fun startOfToday(now: Long): Long {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = now
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    companion object {
        private const val HOUR_MILLIS = 3_600_000L
        private const val MILLIS_PER_DAY = 24 * HOUR_MILLIS

        /** 越界的存档值一律回落到 [TODAY]。 */
        fun ofOrdinal(ordinal: Int): CollectWindow = entries.getOrNull(ordinal) ?: TODAY
    }
}

/**
 * 单个群的翻页上限，换算成无障碍服务里最多滑动多少页。
 */
enum class ScrollLimit(val label: String, val pages: Int) {
    SHORT("40 页", 40),
    NORMAL("80 页", 80),
    DEEP("150 页", 150),
    MAX("500 页", 500),
    ;

    companion object {
        val DEFAULT: ScrollLimit = NORMAL

        /** 越界的存档值一律回落到 [DEFAULT]。 */
        fun ofOrdinal(ordinal: Int): ScrollLimit = entries.getOrNull(ordinal) ?: DEFAULT
    }
}

/**
 * 采集相关的用户设置，存在 SharedPreferences("groupbrief_settings") 里。
 */
class CollectionSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var collectWindow: CollectWindow
        get() = CollectWindow.ofOrdinal(prefs.getInt(KEY_WINDOW, CollectWindow.TODAY.ordinal))
        set(value) {
            prefs.edit().putInt(KEY_WINDOW, value.ordinal).apply()
        }

    var scrollLimit: ScrollLimit
        get() = ScrollLimit.ofOrdinal(prefs.getInt(KEY_SCROLL_LIMIT, ScrollLimit.DEFAULT.ordinal))
        set(value) {
            prefs.edit().putInt(KEY_SCROLL_LIMIT, value.ordinal).apply()
        }

    /** 原始消息保留天数，默认 30 天；日报永久保留。 */
    var retentionDays: Int
        get() = prefs.getInt(KEY_RETENTION_DAYS, DEFAULT_RETENTION_DAYS)
        set(value) {
            prefs.edit().putInt(KEY_RETENTION_DAYS, value.coerceIn(1, 3650)).apply()
        }

    /** 当前采集窗口对应的时间下限，null 表示不限制。 */
    fun stopBeforeMillis(now: Long = System.currentTimeMillis()): Long? =
        collectWindow.stopBeforeMillis(now)

    companion object {
        private const val PREFS_NAME = "groupbrief_settings"
        private const val KEY_WINDOW = "collect_window"
        private const val KEY_SCROLL_LIMIT = "scroll_limit"
        private const val KEY_RETENTION_DAYS = "retention_days"

        const val DEFAULT_RETENTION_DAYS = 30
        val RETENTION_OPTIONS = listOf(7, 30, 90)
    }
}
