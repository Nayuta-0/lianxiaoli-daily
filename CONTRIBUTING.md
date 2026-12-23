# 贡献指南

1. 不要在 issue、测试、截图或提交中包含真实群消息、账号、联系人、token 或其他敏感数据。
2. 新增或修改无障碍采集逻辑前，先说明目标应用版本、节点结构和复现步骤。
3. 优先为纯 Kotlin 的解析、分类和日报逻辑补充单元测试。
4. Android 端申请 `INTERNET` 只用于访问局域网 Bridge；不要新增云端上传或遥测。如确需扩展网络能力，请同时更新 `docs/PRIVACY.md` 和 `SECURITY.md`。
5. 桌面端只通过 OneBot v11 读取用户自有网关的数据；不要提交绕过登录、验证码、风控或付费限制的代码，也不要将 NapCat、SnowLuma、QQ 等第三方二进制和凭据加入仓库。
6. 前端动效组件如来自第三方，请保留来源、许可证和必要的署名，并确认许可证允许在本项目中再分发。
7. 提交前运行：

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Node 侧：

```powershell
cd desktop\groupbrief-bridge; npm ci; npm test
cd ..\groupbrief-desktop; npm test
cd ..\workbuddy-mcp; npm test
```
