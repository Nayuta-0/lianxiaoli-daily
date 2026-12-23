package com.groupbrief.app.ui

import android.content.Context
import android.content.Intent
import com.groupbrief.app.MainActivity

/**
 * 通知点击后跳转的入口约定。
 *
 * 这里不用 PendingIntent 的 extras 直接切 Tab，而是让 Activity 在 onNewIntent 里读，
 * 这样冷启动与热启动行为一致。
 */
object ReportNavigator {

    const val EXTRA_OPEN_REPORT = "com.groupbrief.app.extra.OPEN_REPORT"

    const val TAB_NONE = -1
    const val TAB_TODAY = 0
    const val TAB_GROUPS = 1
    const val TAB_REPORTS = 2
    const val TAB_SETTINGS = 3

    fun intent(context: Context, tab: Int = TAB_REPORTS): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .putExtra(EXTRA_OPEN_REPORT, true)
            .putExtra(EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun tabOf(intent: Intent?): Int {
        val explicit = intent?.getIntExtra(EXTRA_TAB, TAB_NONE) ?: TAB_NONE
        if (explicit != TAB_NONE) return explicit
        return if (intent?.getBooleanExtra(EXTRA_OPEN_REPORT, false) == true) TAB_REPORTS else TAB_NONE
    }

    private const val EXTRA_TAB = "com.groupbrief.app.extra.TAB"
}
