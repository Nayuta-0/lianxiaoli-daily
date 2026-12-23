# WorkBuddy 主处理规则

日期：2026-10-22
状态：用户确认的硬性架构规则

## 原则

OneBot 网关（ NapCat / SnowLuma 等）和 GroupBrief Bridge 只负责：

- 连接 QQ、检查登录状态。
- 按时间窗读取和保存原始消息。
- 下载图片、保存卡片原始数据。
- 提供受保护的本地 API。
- 保存 WorkBuddy 返回的结构化结果。

WorkBuddy 负责全部内容理解和业务判断：

- 通知与闲聊分类。
- 待办、行动项和问答提取。
- 历史 24 小时 / 3 天 / 7 天统计。
- 总结、优先级和缺失信息判断。
- 截止日期、日历回填日期和 DST/时区判断。
- 图片、文件和卡片是否需要用户打开原应用。
- 多群分批、去重、覆盖范围与残缺检查。

Android、网页端和日历只负责展示、完成状态和用户操作，不自行编造业务结论。

## 本地规则的位置

本地规则只允许作为 WorkBuddy 完全不可用时的紧急兜底，且必须明确标记为“本地兜底结果”。正常使用、自动总结和历史统计不得绕过 WorkBuddy。

## 输出要求

WorkBuddy 返回必须包含：

- `todos`、`notices`、`questions`、`worth_reading`
- 每条来源 `source_message_ids`
- 明确的 `deadline` 或 `null`
- `incomplete_fields`
- 覆盖的群、时间窗和未读取群列表

## 下一步实现

1. Bridge 增加 WorkBuddy 历史总结端点。
2. 桌面端增加“近 24 小时 / 3 天 / 7 天”按钮。
3. Android 调用同一 WorkBuddy 端点，不再依赖本地规则分类。
4. 对失败群单独重试并写入覆盖缺口提示。
