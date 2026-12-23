package com.groupbrief.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.groupbrief.app.ui.screens.CalendarScreen
import com.groupbrief.app.ui.screens.GroupsScreen
import com.groupbrief.app.ui.screens.ReportsScreen
import com.groupbrief.app.ui.screens.SettingsScreen
import com.groupbrief.app.ui.screens.TodayScreen
import com.groupbrief.app.ui.viewmodel.MainViewModel

/**
 * 应用外壳。
 *
 * 平板/折叠屏适配（P1-1）：
 * - 宽度 >= 600dp 时用左侧 NavigationRail，否则用底部 NavigationBar
 * - 内容区宽度上限 720dp 并居中，避免日报等宽文本在 10 寸平板上被拉成一行到边
 * 不依赖 material3-window-size-class，直接用 Configuration.screenWidthDp 判断，
 * 少一个依赖、少一个版本兼容点。
 */
@Composable
fun GroupBriefApp(
    viewModel: MainViewModel = viewModel(),
    initialTab: Int = ReportNavigator.TAB_NONE,
) {
    val tabs = remember { listOf("今日", "监控群", "日报", "日历", "设置") }
    var selectedTab by remember {
        mutableIntStateOf(if (initialTab in tabs.indices) initialTab else ReportNavigator.TAB_TODAY)
    }

    val configuration = LocalConfiguration.current
    val wideLayout = configuration.screenWidthDp >= WIDE_LAYOUT_MIN_WIDTH_DP

    val content: @Composable () -> Unit = {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(modifier = Modifier.widthIn(max = CONTENT_MAX_WIDTH)) {
                when (selectedTab) {
                    ReportNavigator.TAB_TODAY -> TodayScreen(viewModel)
                    ReportNavigator.TAB_GROUPS -> GroupsScreen(viewModel)
                    ReportNavigator.TAB_REPORTS -> ReportsScreen(viewModel)
                    else -> SettingsScreen(viewModel)
                }
            }
        }
    }

    if (wideLayout) {
        androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxSize()) {
            NavigationRail {
                tabs.forEachIndexed { index, label ->
                    NavigationRailItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Text(label.take(1)) },
                        label = { Text(label) },
                    )
                }
            }
            content()
        }
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Text(label.take(1)) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding)) { content() }
        }
    }
}

private const val WIDE_LAYOUT_MIN_WIDTH_DP = 600
private val CONTENT_MAX_WIDTH = 720.dp
