# 隐私说明

## 两种消息来源

### Android 无障碍采集

应用在用户手动开启无障碍服务后，读取 QQ 屏幕上已经显示的消息文本与节点信息。采集过程不发送 QQ 消息，也不修改 QQ 数据。

Android 清单申请了 `INTERNET` 与 `ACCESS_NETWORK_STATE`，唯一用途是连接用户自己填写的局域网 Bridge（例如 `http://192.168.0.4:8787`）。Bridge 地址被限制为本机或私有网段地址。应用没有连接云端服务的代码；如果不配置 Bridge，网络权限不会被使用。

### 桌面端 / Bridge

桌面端与 Bridge 通过 OneBot v11 WebSocket 连接用户自行安装的网关（NapCat、SnowLuma 等）。这些网关是独立第三方软件，通常会以 hook 方式接入 QQ，具有自己的协议和隐私规则；本项目不控制它们，也不把它们的账号、Cookie 或 token 写进仓库。

桌面 Web 界面默认只监听 `127.0.0.1:8790`，Bridge 默认只监听 `127.0.0.1:8787`（源码中 Bridge 在未设置 `BRIDGE_HOST` 时会选择私有网卡地址，部署时建议显式设为 `127.0.0.1`）。Bridge 的所有 `/api/v1` 请求都需要本地随机生成的 Bearer token。

## 保存的数据

- 监控群名称、平台、别名与时间窗设置
- 采集到的消息文本、发送者、时间、附件元数据与分类结果
- 生成的通知、待办、日历与总结
- 本地 Bridge 的访问令牌、网关地址与用户主动填写的网关目录

不保存 QQ 密码、Cookie 或其他登录凭据。网关与 WorkBuddy 的登录状态由它们自己管理。

## 保留期限

- Android 原始消息默认保留 30 天，可在设置中调整
- Android 日报保存在本地 Room 数据库，卸载应用会清除应用私有数据；系统备份已关闭
- 桌面端 JSON 数据库保存在 `%LOCALAPPDATA%\GroupBriefDesktop`
- Bridge 的 SQLite 与媒体缓存保存在 `%LOCALAPPDATA%\GroupBriefBridge`

## 外部处理

如果用户点击「一键收集并总结」，待总结的消息片段会被交给本机 WorkBuddy CLI，再由该 CLI 发送给其配置的模型服务。这一步的数据处理受 WorkBuddy 与模型服务提供商的条款约束。不点击总结按钮时不会触发这一步。

## 用户责任

用户必须确保：

- 对相关群聊和消息拥有合法访问权限
- 已取得群成员对内容处理的必要同意
- 使用方式符合 QQ、所用网关和 WorkBuddy 的服务条款以及当地法律
- 不把 token、Cookie、真实聊天记录提交到公开 issue、仓库或群聊中
