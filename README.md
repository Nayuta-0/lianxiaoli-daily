# 连小理日报（GroupBrief）

面向大学生的本地 QQ 群消息整理助手。它把作业、考试、报名通知和闲聊分开，生成「重要通知 / 今日待办 / 日历倒计时」，消息默认只保存在本机。

完整的安装、配置和使用步骤见 [使用手册.md](使用手册.md)。

> 本项目不是腾讯或 QQ 的官方产品。请只处理你本人有权访问并已获得成员同意的群聊。
> 桌面端通过第三方 OneBot v11 网关（例如 NapCat、SnowLuma）读取消息。这类网关通常以 hook QQ 的方式工作，存在账号风控风险，项目不附带也不推荐绕过腾讯的任何安全限制。
> 本项目为个人/学生作品，与大连理工大学官方无关，也与腾讯、NapCat、SnowLuma、WorkBuddy 等无隶属或合作关系。

## 组成

```text
app/                              Android 客户端（Kotlin + Compose）
desktop/groupbrief-desktop/       本地网页界面 + 规则整理 + WorkBuddy 总结调用
desktop/groupbrief-bridge/        本地 OneBot v11 数据桥（SQLite、历史分页、受保护的 API）
desktop/workbuddy-mcp/            将 Bridge 能力暴露给 WorkBuddy 的 MCP 服务
docs/                             架构、隐私、安全和开发记录
```

支持两种消息来源：

1. **Android 无障碍采集**：在手机屏幕内读取已显示的 QQ 群消息，不发送 QQ 消息。
2. **OneBot v11 网关**：桌面端与 Bridge 连接 NapCat、SnowLuma 等网关的 WebSocket（默认 `ws://127.0.0.1:3001`）。网关不包含在本仓库中。

## 功能

- 按群组和时间窗收集消息，去重并过滤噪声
- 规则引擎生成通知、待办和日历倒计时
- 识别 `HH:mm`、`星期天`、`08/10`、`10月12日` 等 QQ 时间标签
- 卡片消息只总结可见信息，并提示打开 QQ 或原应用
- 可选调用本机 WorkBuddy CLI 做 AI 总结（未安装时其余功能仍可用）
- 消息默认保存在本机；Android 端支持调整原始消息保留天数

## 桌面端运行要求

- Windows 10/11
- Node.js 22.22.2 或更高
- 一个已登录 QQ 的 OneBot v11 网关（NapCat 或 SnowLuma，二选一）

Bridge 首次安装依赖：

```powershell
cd desktop\groupbrief-bridge
npm ci
```

桌面网页端没有 npm 依赖，也不需要前端构建步骤；界面样式和状态指示均由仓库内文件直接提供。

启动 Bridge：

```powershell
cd desktop\groupbrief-bridge
npm start
```

启动网页端：

```powershell
cd desktop\groupbrief-desktop
$env:HOST = '127.0.0.1'
$env:PORT = '8790'
npm start
```

打开 `http://127.0.0.1:8790/`。Bridge 默认端口为 `8787`，未设置 `BRIDGE_HOST` 时会选择本机私有网卡地址（便于手机访问）；如果只需要本机使用，可设置 `$env:BRIDGE_HOST = '127.0.0.1'`。访问令牌保存在 `%LOCALAPPDATA%\GroupBriefBridge\bridge-config.json`，不要将这个文件发给别人。

### 网关配置

网页端会按以下顺序寻找网关：

1. 环境变量 `ONEBOT_WS` 与 `ONEBOT_TOKEN`（显式覆盖）
2. `settings.json` 中保存的网关目录
3. 常见目录扫描：NapCat 的 `config/onebot11_*.json`，SnowLuma 的 `config/onebot_<QQ>.json`
4. 也可以在网页端「OneBot 网关设置」中手动填写 NapCat 或 SnowLuma 的安装目录

可用的环境变量：

| 变量 | 用途 |
|---|---|
| `ONEBOT_WS` | 网关 WebSocket 地址，例如 `ws://127.0.0.1:3001` |
| `ONEBOT_TOKEN` | 网关 WebSocket 的 access token |
| `ONEBOT_ROOT` | 网关安装目录，用于自动读取配置 |
| `NAPCAT_WS` / `NAPCAT_TOKEN` / `NAPCAT_ROOT` | 兼容旧配置的别名 |

Bridge 同样会读取这些变量和上述网关配置；`/api/v1/status` 会返回当前识别到的网关类型与 QQ 登录状态。

### AI 总结（可选）

桌面端「一键收集并总结」会调用本机 WorkBuddy/CodeBuddy CLI。它需要：

- 已安装并登录 WorkBuddy（LearnBuddy）；
- 能定位到 CLI（`resources\app.asar.unpacked\cli\bin\codebuddy` 或旧的 `cli\dist\codebuddy.js`）。

可用环境变量覆盖：

| 变量 | 用途 |
|---|---|
| `WORKBUDDY_CLI` | 指向 `codebuddy` 或 `codebuddy.js` |
| `WORKBUDDY_NODE` | 运行 CLI 的 `node.exe` |
| `WORKBUDDY_MODEL` | 指定模型；不填则使用 `kimi-k2.5` |

找不到 CLI 时，总结接口会返回清晰错误；收集、待办、通知、日历仍可正常使用。

## Android 端

要求：Android 8.0（API 26）或更高、已登录 QQ、在系统设置中开启本应用的无障碍服务。

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

Debug APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。

Android 清单申请了 `INTERNET` 与 `ACCESS_NETWORK_STATE`，用于访问局域网内的本机 Bridge；应用不会把消息上传到云端。如果不使用 Bridge，可以自行移除网络相关依赖后再构建。无障碍采集依赖 QQ 的界面结构，QQ 升级后可能需要调整解析规则。

## 数据与隐私

- 桌面端数据：`%LOCALAPPDATA%\GroupBriefDesktop`（JSON）
- Bridge 数据：`%LOCALAPPDATA%\GroupBriefBridge`（SQLite 与媒体缓存）
- Android 数据：应用私有 Room 数据库；原始消息默认保留 30 天且可在设置中调整
- 群消息不会由本项目上传到外部服务器；WorkBuddy 总结会把待总结文本交给本机 WorkBuddy CLI 及其配置的模型服务
- 不要提交 `config/`、token、Cookie、账号凭据或真实聊天记录

详见 [docs/PRIVACY.md](docs/PRIVACY.md) 与 [SECURITY.md](SECURITY.md)。

## 安全边界

- 只读取群消息，不发送 QQ 消息，不执行群管理操作
- 不绕过 QQ 或第三方网关的登录、验证或付费限制
- 第三方网关和 WorkBuddy 有各自的用户协议与隐私政策，使用前请自行确认
- 网页端默认只监听 `127.0.0.1`；Bridge 默认选择一个私有网卡地址以便手机配对，可用 `BRIDGE_HOST=127.0.0.1` 限制为本机。如改为局域网访问，请设置防火墙规则并保护 token

## 构建说明

Android 需要 JDK 17、Android SDK Platform 35 与 Build Tools 35.0.1。Gradle Wrapper 版本为 8.11.1。Windows 中文路径下若 Android Gradle Plugin 报路径错误，可把工程放到纯 ASCII 路径，或确认 `android.overridePathCheck=true` 实际生效。

## 历史与许可

本项目早期版本曾以 `GroupBrief` 名称开发和分发；`docs/RECONSTRUCTION.md` 记录了根据公开行为与自有 APK 证据重建 Android 源码的说明。仓库不包含腾讯、QQ、NapCat、SnowLuma 或 WorkBuddy 的闭源二进制与用户数据。

许可证：MIT，见 [LICENSE](LICENSE)。第三方依赖声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
