---
name: groupbrief-summary
description: Use when summarizing QQ group messages, notices, deadlines, todos, questions, or worthwhile links from GroupBrief/NapCat.
---

# GroupBrief QQ 群总结

只分析 `groupbrief_*` 工具返回的真实消息，不编造事件、人员、日期或截止时间。

## 流程

1. 调用 `groupbrief_status`。若 `qq.loggedIn` 为 false，停止并提示用户先在电脑上打开 NapCat WebUI 登录 QQ。
2. 明确用户要求的群和时间窗。缺少时间窗时询问用户，不自行扩大到几个月。
3. 对用户指定的群调用 `groupbrief_sync_window`，然后调用 `groupbrief_get_window`。
4. 按群分批分析，避免一次上下文过大。最后按 `sourceMessageIds` 去重合并。
5. 使用 `groupbrief_submit_summary` 提交四类结果。

## 输出质量

- 每条必须有 `source_message_ids`，并尽量说明“谁、做了什么、何时、要做什么、截止时间、来源群”。
- 标题不得只有发送者姓名、昵称或角色。信息不完整时在 `incomplete_fields` 明确写出缺失字段。
- 截止时间只能来自消息明确内容或可解释的时间表达；无法确定时返回 `null`，不要猜。
- 小程序、文章卡片只总结可见标题和说明，并标记“需打开 QQ 或原应用查看”；不要虚构卡片正文。
- 群内问答只收录有明确问题或明确回答的内容。
- 提交失败或状态未登录时，不得声称总结已保存。
