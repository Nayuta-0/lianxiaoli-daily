package com.groupbrief.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groupbrief.app.data.settings.BridgeSettings
import com.groupbrief.app.ui.viewmodel.MainViewModel

@Composable
fun BridgeSettingsCard(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { BridgeSettings(context) }
    var url by remember { mutableStateOf(settings.baseUrl) }
    var token by remember { mutableStateOf(settings.token) }
    val status by viewModel.bridgeStatus.collectAsStateWithLifecycle()

    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("电脑 Bridge", style = MaterialTheme.typography.titleMedium)
            Text("手机与电脑需在同一局域网。NapCat 未登录 QQ 时不会同步。", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("地址，例如 http://192.168.1.10:8787") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("访问令牌") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { viewModel.saveAndTestBridge(url, token) }, modifier = Modifier.fillMaxWidth()) {
                Text("保存并测试连接")
            }
            status?.let {
                Text(
                    when {
                        !it.napcatConnected -> "NapCat 未连接"
                        !it.qqLoggedIn -> "NapCat 已连接，QQ 未登录，请在电脑打开 NapCat WebUI"
                        else -> "QQ 已登录：${it.nickname.orEmpty()} ${it.selfId.orEmpty()}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
