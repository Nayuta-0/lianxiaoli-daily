# 完整性审计记录

## 审计方法

1. 使用 REA 读取 GroupBrief 0.1.7 APK。
2. 枚举 `com.groupbrief.app` 下的 83 个应用类。
3. 对比当前 Kotlin 源码中的类、字段、日报模型和展示链路。
4. 对 JADX 首次失败的关键方法执行第二次方法级扫描；方法级反编译失败时保留完整 smali 作为行为证据。
5. 对发现的缺口先写失败测试，再修改实现并运行完整测试、Lint 和 APK 构建。

## 第二次扫描覆盖的关键方法

- `ChatAccessibilityService.ensureAtHomeScreen`
- `ChatAccessibilityService.openGroup`
- `ChatAccessibilityService.tryOpenBy`

这些方法在首次整类反编译时出现 StackOverflow 或未反编译错误，第二次扫描返回了完整 smali，用于核对返回键重试、搜索、结果点击和标题校验流程。

## 已发现并补齐的缺口

### 1. 日报问答信息被丢弃

原版日报包含：

- 重要通知
- 今日待办
- 群内问答
- 值得一看

当前重建版虽然生成了 `qas` 和 `noteworthy`，但文本模板和 Compose UI 只展示“通知 / 待办”，导致问答与值得一看的信息在展示层丢失。

修复：

- 文本日报恢复四类板块。
- Compose 日报卡恢复四类板块。
- 问答显示提问人、群名、回答人和回答内容；无人回答时显示明确文案。
- 摘要与通知栏简报恢复四类数量统计。
- 增加无内容时的各板块提示。

### 2. WorkManager 前台服务类型不一致

定时采集 Worker 使用 `dataSync` 前台服务类型，但 Manifest 仅声明 `specialUse`，Android 14+ 可能因权限或服务类型不匹配拒绝执行。

修复：

- Worker 在 Android 14+ 使用 `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`。
- 为 `SystemForegroundService` 合并声明 `specialUse` 类型和 subtype 属性。
- 构建后通过 APK Manifest 检查确认两个前台服务均声明 `specialUse`。

## 验证结果

- 单元测试：40 项，0 失败
- Android Lint：0 errors，0 warnings
- Debug APK：构建成功
- Manifest：当前只声明 QQ 包可见性与无障碍监听；微信、学习通已停用
- 前台服务：`CollectionForegroundService` 与 `SystemForegroundService` 均为 `specialUse`
