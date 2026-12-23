package com.groupbrief.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.groupbrief.app.data.settings.CollectWindow
import com.groupbrief.app.data.settings.CollectionSettings
import com.groupbrief.app.data.settings.ScrollLimit
import com.groupbrief.app.service.AccessibilityUtils
import com.groupbrief.app.ui.components.BridgeSettingsCard
import com.groupbrief.app.ui.viewmodel.MainViewModel

@Composable
fun SettingsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { CollectionSettings(context) }

    var accessibilityEnabled by remember {
        mutableStateOf(AccessibilityUtils.isAccessibilityServiceEnabled(context))
    }
    val accessibilityConnected = AccessibilityUtils.isConnected()
    var ignoringBattery by remember {
        mutableStateOf(AccessibilityUtils.isIgnoringBatteryOptimizations(context))
    }
    var notificationsAllowed by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            } else {
                true
            },
        )
    }
    var retentionDays by remember { mutableIntStateOf(settings.retentionDays) }
    var scrollLimit by remember { mutableStateOf(settings.scrollLimit) }
    var collectWindow by remember { mutableStateOf(settings.collectWindow) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notificationsAllowed = granted }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BridgeSettingsCard(viewModel)
        Text("设置", style = MaterialTheme.typography.headlineSmall)

        // ---- 采集环境自检 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("采集环境自检", style = MaterialTheme.typography.titleMedium)
                CheckRow("无障碍已授权", accessibilityEnabled)
                CheckRow("无障碍服务已连接", accessibilityConnected)
                CheckRow("通知权限", notificationsAllowed)
                CheckRow("已忽略电池优化", ignoringBattery)
                Text(
                    "部分手机（小米/华为/OPPO/vivo 等）还需要在系统设置里允许「自启动」与「后台弹出界面」，" +
                        "否则定时采集会被拦截、无法自动打开目标应用。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        AccessibilityUtils.openAccessibilitySettings(context)
                        accessibilityEnabled = AccessibilityUtils.isAccessibilityServiceEnabled(context)
                    }) { Text("打开系统设置") }
                    OutlinedButton(onClick = {
                        AccessibilityUtils.openAppDetailsSettings(context)
                    }) { Text("应用详情") }
                }
            }
        }

        // ---- 通知 ----
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsAllowed) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("通知权限", style = MaterialTheme.typography.titleMedium)
                    Text("用于显示采集进度和采集完成提醒。")
                    Button(onClick = {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }) { Text("允许通知") }
                }
            }
        }
        // ---- 采集范围 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("采集范围", style = MaterialTheme.typography.titleMedium)
                Text(
                    "往回翻历史消息时，翻到这个时间点之前的消息就停止。",
                    style = MaterialTheme.typography.bodySmall,
                )
                CollectWindow.entries.forEach { option ->
                    ChoiceRow(option.label, option == collectWindow) {
                        collectWindow = option
                        settings.collectWindow = option
                    }
                }
            }
        }

        // ---- 页数上限 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("采集页数上限", style = MaterialTheme.typography.titleMedium)
                Text(
                    "每个群最多往回翻多少页。翻到「采集范围」的时间边界会自动停，不会硬翻满。",
                    style = MaterialTheme.typography.bodySmall,
                )
                ScrollLimit.entries.forEach { option ->
                    ChoiceRow(option.label, option == scrollLimit) {
                        scrollLimit = option
                        settings.scrollLimit = option
                    }
                }
                Text(
                    "页数越大翻得越久：一个群约 1~2 秒/页，可以先试 80 页再看要不要加。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ---- 本地数据 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("本地数据", style = MaterialTheme.typography.titleMedium)
                Text("原始消息保留 $retentionDays 天，之后清理。日报会永久保留。")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollectionSettings.RETENTION_OPTIONS.forEach { days ->
                        ChoiceChip("$days 天", days == retentionDays) {
                            retentionDays = days
                            settings.retentionDays = days
                        }
                    }
                }
                Text("第一版数据仅保存在本机，不上传网络。", style = MaterialTheme.typography.bodySmall)
            }
        }

        // ---- 自动生成 ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("自动生成", style = MaterialTheme.typography.titleMedium)
                Text("每天 22:00 自动采集，22:30 自动生成日报。")
                Text(
                    "注意：采集需要屏幕处于解锁点亮状态。锁屏时会跳过本次并给出通知提醒。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            if (ok) "已开启" else "未开启",
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick) { Text(label) }
    }
}
