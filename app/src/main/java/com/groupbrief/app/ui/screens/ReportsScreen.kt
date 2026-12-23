package com.groupbrief.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groupbrief.app.data.local.ReportPayloadCodec
import com.groupbrief.app.ui.components.DailyReportCard
import com.groupbrief.app.ui.viewmodel.MainViewModel

@Composable
fun ReportsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf<String?>(null) }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text("历史日报", style = MaterialTheme.typography.headlineSmall)

        if (reports.isEmpty()) {
            Text(
                "还没有生成过日报。",
                modifier = Modifier.padding(top = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }

        Text(
            "点击某一天展开或收起。",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
        )

        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(reports, key = { it.reportDate }) { report ->
                val isExpanded = expanded == report.reportDate
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = if (isExpanded) null else report.reportDate },
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(report.reportDate, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "共 ${report.totalMessages} 条 · 闲聊 ${report.noiseCount} 条",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(if (isExpanded) "收起" else "展开", style = MaterialTheme.typography.bodySmall)
                        if (isExpanded) {
                            val payload = remember(report.payloadJson) {
                                ReportPayloadCodec.decode(report.payloadJson)
                            }
                            if (payload != null) {
                                DailyReportCard(payload)
                            } else {
                                Text(
                                    text = report.reportText,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
