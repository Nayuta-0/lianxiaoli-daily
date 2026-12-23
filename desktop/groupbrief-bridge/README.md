# GroupBrief Bridge

本地 OneBot v11 数据桥。连接用户自己的 NapCat、SnowLuma 或其他 OneBot v11 网关，只读取群消息，不发送消息或执行群管理操作。

## 启动

```powershell
npm ci
npm start
```

需要 Node.js 22.22.2 或更高版本。

网关发现顺序：

1. `ONEBOT_WS` / `ONEBOT_TOKEN`（或旧别名 `NAPCAT_WS` / `NAPCAT_TOKEN`）
2. `ONEBOT_ROOT`、`SNOWLUMA_HOME`、`NAPCAT_ROOT` 指定的网关目录
3. 常见目录扫描，自动读取 NapCat 的 `config/onebot11_*.json` 或 SnowLuma 的 `config/onebot_<QQ>.json`

也可以显式指定目录：

```powershell
.\scripts\start.ps1 -GatewayRoot 'D:\SnowLuma-2.4.0-portable'
```

Token 只会被发送给网关，不会写进日志或 API 响应。

## 获取手机配对令牌

只在需要配置手机时运行：

```powershell
.\scripts\show-token.ps1
```

默认配置和数据库位于 `%LOCALAPPDATA%\GroupBriefBridge`。

## 开发

```powershell
npm install
npm test
```

所有 API 使用 `/api/v1` 前缀和 Bearer token。QQ 未登录时 `/sync` 会返回错误，不会执行同步。

`/api/v1/status` 会返回当前识别到的网关类型（`gateway.type`、`gateway.name`）、WebSocket 地址与 QQ 登录状态。
