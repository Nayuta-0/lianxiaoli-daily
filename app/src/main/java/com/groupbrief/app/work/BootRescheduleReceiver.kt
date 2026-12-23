package com.groupbrief.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 开机 / 应用更新后重排每日任务。
 *
 * 国内 ROM 默认拦截第三方自启，这个 Receiver 不一定会被触发；
 * 界面上的「采集环境自检」需要把这一点明确告诉用户。
 */
class BootRescheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> DailyWorkScheduler.schedule(context)
        }
    }
}
