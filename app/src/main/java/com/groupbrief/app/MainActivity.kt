package com.groupbrief.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import com.groupbrief.app.ui.GroupBriefApp
import com.groupbrief.app.ui.ReportNavigator
import com.groupbrief.app.ui.theme.GroupBriefTheme

class MainActivity : ComponentActivity() {

    /** 通知点击携带的目标 Tab；Compose 直接观察它，onNewIntent 里改值即可完成切换。 */
    private val requestedTab = mutableIntStateOf(ReportNavigator.TAB_NONE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedTab.intValue = ReportNavigator.tabOf(intent)
        setContent {
            GroupBriefTheme {
                GroupBriefApp(initialTab = requestedTab.intValue)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTab.intValue = ReportNavigator.tabOf(intent)
    }
}


