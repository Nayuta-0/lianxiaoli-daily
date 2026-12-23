package com.groupbrief.app.domain.model

/**
 * 采集目标平台。微信和学习通保留枚举仅用于兼容历史数据，不再采集。
 */
enum class PlatformType(
    val packageName: String,
    val displayName: String,
    val enabled: Boolean = true,
) {
    WECHAT("com.tencent.mm", "微信", enabled = false),
    QQ("com.tencent.mobileqq", "QQ", enabled = true),
    CHAOXING("com.chaoxing.mobile", "学习通", enabled = false),
    ;

    /** 首页底部/侧边导航的稳定文本，用来判断是否已经回到目标 App 主界面。 */
    val homeTabKeywords: List<String>
        get() = when (this) {
            WECHAT -> listOf("微信", "通讯录", "发现", "我")
            QQ -> listOf("消息", "联系人", "动态", "看点", "频道")
            CHAOXING -> listOf("首页", "消息", "课程", "我")
        }
    companion object {
        /** 界面上可选的平台。 */
        val selectable: List<PlatformType> = entries.filter { it.enabled }

        /** 默认平台。 */
        val default: PlatformType = QQ

        /** 无障碍服务需要监听的包名。 */
        val monitoredPackages: List<String> = entries.filter { it.enabled }.map { it.packageName }

        val monitoredPackageNames: String = monitoredPackages.joinToString(",")

        fun fromPackageName(packageName: String?): PlatformType? =
            entries.firstOrNull { it.packageName == packageName }

        /** 从数据库或 JSON 里读平台名；未知值一律回落到默认平台，避免旧数据解析崩溃。 */
        fun fromStorage(raw: String?): PlatformType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
    }
}

