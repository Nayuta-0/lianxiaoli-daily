package com.groupbrief.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.data.network.BridgeGroupDto
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.ui.viewmodel.MainViewModel

@Composable
fun GroupsScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TargetGroupEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var importingRemote by remember { mutableStateOf(false) }
    val remoteGroups by viewModel.remoteGroups.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("监控群", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    importingRemote = true
                    viewModel.loadRemoteGroups()
                }) { Text("从 NapCat 导入") }
                Button(onClick = { creating = true }) { Text("添加") }
            }
        }

        if (groups.isEmpty()) {
            Text(
                "还没有监控群。添加后会自动打开对应 App 定位群聊。",
                modifier = Modifier.padding(top = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(groups, key = { it.id }) { group ->
                GroupCard(
                    group = group,
                    onToggle = { viewModel.setGroupEnabled(group, it) },
                    onEdit = { editing = group },
                    onDelete = { viewModel.deleteGroup(group) },
                )
            }
        }
    }

    if (importingRemote) {
        AlertDialog(
            onDismissRequest = { importingRemote = false },
            title = { Text("选择 NapCat 群") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (remoteGroups.isEmpty()) Text("没有读取到群，请检查 Bridge 和 QQ 登录状态")
                    remoteGroups.take(30).forEach { group ->
                        OutlinedButton(
                            onClick = {
                                viewModel.importRemoteGroup(group)
                                importingRemote = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("${group.groupName}（${group.memberCount} 人）") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { importingRemote = false }) { Text("关闭") } },
        )
    }

    if (creating) {
        GroupEditDialog(
            title = "添加监控群",
            initialName = "",
            initialAliases = "",
            initialPlatform = PlatformType.default,
            onDismiss = { creating = false },
            onConfirm = { platform, name, aliases ->
                viewModel.addGroup(platform, name, aliases)
                creating = false
            },
        )
    }

    editing?.let { group ->
        GroupEditDialog(
            title = "编辑监控群",
            initialName = group.displayName,
            initialAliases = group.aliases,
            initialPlatform = runCatching { PlatformType.valueOf(group.platform) }.getOrNull()?.takeIf { it.enabled } ?: PlatformType.default,
            onDismiss = { editing = null },
            onConfirm = { platform, name, aliases ->
                viewModel.updateGroup(group, platform, name, aliases)
                editing = null
            },
        )
    }
}

@Composable
private fun GroupCard(
    group: TargetGroupEntity,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(group.displayName, style = MaterialTheme.typography.titleMedium)
                    val platform = runCatching { PlatformType.valueOf(group.platform) }
                        .getOrDefault(PlatformType.default)
                    Text(platform.displayName, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = group.enabled, onCheckedChange = onToggle)
            }
            if (group.aliases.isNotBlank()) {
                Text("群号：${group.aliases}", style = MaterialTheme.typography.bodySmall)
            }
            group.lastStatus?.let {
                Text("最近状态：$it", style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit) { Text("编辑") }
                TextButton(onClick = onDelete) { Text("删除") }
            }
        }
    }
}

@Composable
private fun GroupEditDialog(
    title: String,
    initialName: String,
    initialAliases: String,
    initialPlatform: PlatformType,
    onDismiss: () -> Unit,
    onConfirm: (PlatformType, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var aliases by remember { mutableStateOf(initialAliases) }
    var platform by remember { mutableStateOf(initialPlatform) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlatformType.selectable.forEach { candidate ->
                        if (candidate == platform) {
                            Button(onClick = { platform = candidate }) { Text(candidate.displayName) }
                        } else {
                            OutlinedButton(onClick = { platform = candidate }) { Text(candidate.displayName) }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("群名称") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = aliases,
                    onValueChange = { aliases = it },
                    label = { Text("群号（可选，多个用逗号分隔）") },
                    supportingText = { Text("方便区分同名群；搜索群名失败时会依次用群号重试") },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onConfirm(platform, name.trim(), aliases.trim()) },
            ) { Text(if (initialName.isBlank()) "添加" else "保存修改") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
