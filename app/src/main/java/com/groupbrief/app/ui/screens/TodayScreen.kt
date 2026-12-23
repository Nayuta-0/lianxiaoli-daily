package com.groupbrief.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groupbrief.app.domain.report.ReportTexts
import com.groupbrief.app.service.AccessibilityUtils
import com.groupbrief.app.ui.components.DailyReportCard
import com.groupbrief.app.ui.viewmodel.MainViewModel

@Composable
fun TodayScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bundle by viewModel.todayBundle.collectAsStateWithLifecycle()
    val collecting by viewModel.collecting.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val accessibilityEnabled = AccessibilityUtils.isAccessibilityServiceEnabled(context)

    LaunchedEffect(Unit) { viewModel.refreshCollectingState() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("今日群消息", style = MaterialTheme.typography.headlineSmall)

        if (!accessibilityEnabled) {
            Card {
                Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
                    Text("需要开启无障碍权限", style = MaterialTheme.typography.titleMedium)
                    Text("开启后，App 才能打开指定群聊并读取屏幕消息。")
                    Button(onClick = { AccessibilityUtils.openAccessibilitySettings(context) }) {
                        Text("前往开启")
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                modifier = Modifier.weight(1f),
                enabled = !collecting && accessibilityEnabled,
                onClick = { viewModel.collectNow() },
            ) {
                Text(if (collecting) "采集中…" else "立即采集")
            }
            if (collecting) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.stopCollecting() },
                ) {
                    Text("停止")
                }
            } else {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.regenerateToday() },
                ) {
                    Text("重新生成")
                }
            }
        }

        if (collecting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(progress ?: "正在采集…", style = MaterialTheme.typography.bodySmall)
        }

        message?.let { text ->
            Card {
                Column(Modifier.padding(14.dp)) {
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("今日日报", style = MaterialTheme.typography.titleMedium)
                val report = bundle?.report
                if (report != null) {
                    Text(
                        text = ReportTexts.briefLine(report),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                if (report != null) {
                    // 结构化四类展示：重要通知 / 今日待办 / 群内问答 / 值得一看
                    DailyReportCard(report)
                } else {
                    Text(
                        text = bundle?.entity?.reportText ?: ReportTexts.emptyHint(),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

