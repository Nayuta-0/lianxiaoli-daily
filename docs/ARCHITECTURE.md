## OneBot Bridge 数据流（桌面端）

1. Bridge 连接一个 OneBot v11 正向 WebSocket 网关（NapCat、SnowLuma 等），默认 `ws://127.0.0.1:3001`。
2. 同步前调用 `get_login_info`；WebSocket 在线但 QQ 未登录时拒绝同步。
3. 按群使用 `get_group_msg_history` 和 `reverseOrder` 向前分页。
4. 消息按 `[start_at, end_at)` 过滤并写入 SQLite。
5. 图片下载到本地媒体目录；卡片解析标题并保留手动打开提示。
6. `/api/v1` 使用 Bearer token 提供状态、群、消息、附件和总结接口。
7. WorkBuddy MCP 通过同一 API 读取消息并回写四类总结。
# 架构说明

## 数据流

1. `MainViewModel` 或 WorkManager 触发 `CollectOnceUseCase`。
2. `CollectionOrchestrator` 读取启用的监控群并逐个处理。
3. `AccessibilityMessageCollector` 调用 `ChatAccessibilityService`。
4. 无障碍服务打开目标应用、搜索群聊、读取屏幕节点并向上翻页。
5. `ScreenTextParser` 把屏幕文本解析为消息候选。
6. `MessageClassifier` 完成分类、截止日期识别和噪声过滤。
7. `MessageRepository` 按指纹去重并写入 Room。
8. `DailyReportGenerator` 合并通知、生成待办并构造日报。
9. Compose UI 展示日报；`DailyReportFormatter` 输出文本版本。

## 关键边界

- 无障碍直采模式本身不执行网络请求；使用 Bridge 同步时才访问用户填写的局域网 Bridge。
- 直接采集不使用账号 Cookie、私有 API 或协议逆向接口。
- 直接采集只依赖 Android 无障碍节点和用户手动登录的目标应用。
- 采集过程中需要前台服务和屏幕保持可交互。
- 日报生成本身不依赖目标应用在线。

## 平台适配

当前只启用 QQ，平台包名为 `com.tencent.mobileqq`。微信和学习通只保留枚举值用于读取历史数据，不会出现在选择器、不会进入无障碍监听列表，也不会被采集。

群搜索、消息行解析和翻页使用 QQ 无障碍策略。QQ 日期标签支持 `HH:mm`、`星期天`、`08/10`、`10月12日` 和带年份的日期格式。
