# 逆向重建记录

## 基线

- APK：`GroupBrief-0.1.7-debug.apk`
- SHA-256：`6ec8fc417d3913c5c6e8fe2417243e1f985504dfccbf291c1e869c007470afaa`
- 包名：`com.groupbrief.app`
- versionName：`0.1.7`
- versionCode：`8`
- minSdk：`26`
- targetSdk：`35`

## 分析工具

- [morluto/rea](https://github.com/morluto/rea)：MIT
- `jadx-headless-mcp 0.7.1`：Apache-2.0
- JAR SHA-256：`6e5eacf500b64292bfb73c49797c1958f6ee44646e43e868039ae7feb573ff75`

## 取证结论

REA 读取到 6541 个类，其中 `com.groupbrief.app` 应用类 83 个。主要组件包括：

- `MainActivity`
- `ChatAccessibilityService`
- `CollectionForegroundService`
- Room 数据库与 DAO
- WorkManager 采集/日报任务
- Compose 页面
- 屏幕文本解析、消息分类与日报生成器

## 重建原则

- 反编译输出仅用于确认类关系、字段、方法和可观察行为。
- 发布仓库只包含重新整理的 Kotlin 源码、资源和文档。
- 不发布 APK 中的第三方二进制、反编译 Java 原文或用户数据。
- 对 0.1.7 已知的前台服务启动缺陷、锁屏采集缺陷和大屏布局问题采用修复后的实现。
- 无法通过静态分析确认的运行时行为，明确列为需要在真机验证的限制。

## 验证范围

- 单元测试覆盖平台清单、文本解析、分类、日报生成和翻页停止策略。
- Gradle 编译与 APK 清单检查用于确认构建完整性。
- 无障碍采集链路仍需在安装目标应用的实体设备上验证。
